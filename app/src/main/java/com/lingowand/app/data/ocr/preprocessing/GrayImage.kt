package com.lingowand.app.data.ocr.preprocessing

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin 8-bit grayscale image buffer (`0..255` luminance) enabling deterministic,
 * unit-testable computer-vision preprocessing without requiring Android Bitmap instrumentation.
 */
class GrayImage(
    val width: Int,
    val height: Int,
    val data: IntArray = IntArray(width * height),
) {
    init {
        require(width > 0 && height > 0) { "Image dimensions must be positive ($width x $height)" }
        require(data.size == width * height) { "Buffer size mismatch" }
    }

    fun get(x: Int, y: Int): Int =
        data[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)]

    fun set(x: Int, y: Int, value: Int) {
        data[y * width + x] = value.coerceIn(0, 255)
    }

    fun copy(): GrayImage = GrayImage(width, height, data.copyOf())

    /**
     * 8. Blur detection via 3x3 discrete Laplacian variance.
     * Lower values indicate fewer sharp edges (blurry capture).
     */
    fun computeLaplacianVariance(): Double {
        if (width < 3 || height < 3) return 0.0
        var sum = 0.0
        var sumSq = 0.0
        var count = 0
        for (y in 1 until height - 1) {
            val row = y * width
            for (x in 1 until width - 1) {
                val center = data[row + x]
                val lap = (
                    data[row - width + x] +
                        data[row + width + x] +
                        data[row + x - 1] +
                        data[row + x + 1] -
                        4 * center
                    ).toDouble()
                sum += lap
                sumSq += lap * lap
                count++
            }
        }
        if (count == 0) return 0.0
        val mean = sum / count
        return (sumSq / count) - (mean * mean)
    }

    /**
     * 3. Edge-preserving 3x3 denoising (weighted median/trimmed mean to preserve thin Indic strokes).
     */
    fun denoiseEdgePreserving(): GrayImage {
        val out = IntArray(data.size)
        val window = IntArray(9)
        for (y in 0 until height) {
            for (x in 0 until width) {
                var idx = 0
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        window[idx++] = get(x + dx, y + dy)
                    }
                }
                window.sort()
                // Blend center-3 trimmed mean (75%) with original (25%) to avoid blurring fine diacritics.
                val trimmed = (window[3] + window[4] + window[5]) / 3
                val orig = get(x, y)
                out[y * width + x] = ((trimmed * 3 + orig) / 4).coerceIn(0, 255)
            }
        }
        return GrayImage(width, height, out)
    }

    /**
     * 9. Shadow and glare reduction via integral-image local background estimation + division
     * and specular highlight roll-off.
     */
    fun normalizeShadowAndGlare(): GrayImage {
        val radius = (min(width, height) / 14).coerceIn(12, 64)
        val bg = boxFilter(radius)
        val out = IntArray(data.size)
        for (i in data.indices) {
            val pixel = data[i].toFloat()
            val localBg = bg.data[i].coerceAtLeast(24).toFloat()
            // Compress harsh glare peaks above 245 before division normalization.
            val glareSoftened = if (pixel > 245f) 245f + (pixel - 245f) * 0.35f else pixel
            val normalized = (glareSoftened / localBg) * 215f
            out[i] = normalized.roundToInt().coerceIn(0, 255)
        }
        return GrayImage(width, height, out)
    }

    /**
     * 4. Contrast enhancement using tile-based CLAHE (Contrast Limited Adaptive Histogram Equalization).
     */
    fun enhanceContrastClahe(gridX: Int = 4, gridY: Int = 4, clipLimitFactor: Float = 2.5f): GrayImage {
        val gx = gridX.coerceAtLeast(1)
        val gy = gridY.coerceAtLeast(1)
        val tileW = max(1, width / gx)
        val tileH = max(1, height / gy)

        val luts = Array(gy) { Array(gx) { IntArray(256) } }

        for (ty in 0 until gy) {
            val y0 = ty * tileH
            val y1 = if (ty == gy - 1) height else min(height, y0 + tileH)
            for (tx in 0 until gx) {
                val x0 = tx * tileW
                val x1 = if (tx == gx - 1) width else min(width, x0 + tileW)
                val hist = IntArray(256)
                var count = 0
                for (y in y0 until y1) {
                    val row = y * width
                    for (x in x0 until x1) {
                        hist[data[row + x]]++
                        count++
                    }
                }
                if (count == 0) continue

                val clipLimit = max(1, (clipLimitFactor * count / 256f).roundToInt())
                var excess = 0
                for (b in 0..255) {
                    if (hist[b] > clipLimit) {
                        excess += hist[b] - clipLimit
                        hist[b] = clipLimit
                    }
                }
                val bonus = excess / 256
                for (b in 0..255) {
                    hist[b] += bonus
                }

                var cdf = 0
                val lut = luts[ty][tx]
                for (b in 0..255) {
                    cdf += hist[b]
                    lut[b] = ((cdf.toFloat() / count) * 255f).roundToInt().coerceIn(0, 255)
                }
            }
        }

        val out = IntArray(data.size)
        for (y in 0 until height) {
            val fty = ((y + 0.5f) / tileH - 0.5f).coerceIn(0f, (gy - 1).toFloat())
            val ty0 = fty.toInt()
            val ty1 = min(gy - 1, ty0 + 1)
            val wy = fty - ty0
            val row = y * width
            for (x in 0 until width) {
                val ftx = ((x + 0.5f) / tileW - 0.5f).coerceIn(0f, (gx - 1).toFloat())
                val tx0 = ftx.toInt()
                val tx1 = min(gx - 1, tx0 + 1)
                val wx = ftx - tx0

                val v = data[row + x]
                val v00 = luts[ty0][tx0][v]
                val v10 = luts[ty0][tx1][v]
                val v01 = luts[ty1][tx0][v]
                val v11 = luts[ty1][tx1][v]

                val top = v00 * (1f - wx) + v10 * wx
                val bot = v01 * (1f - wx) + v11 * wx
                out[row + x] = (top * (1f - wy) + bot * wy).roundToInt().coerceIn(0, 255)
            }
        }
        return GrayImage(width, height, out)
    }

    /**
     * 6. Image sharpening via unsharp masking (`I + amount * (I - blurred)`).
     */
    fun sharpenUnsharpMask(amount: Float = 0.65f): GrayImage {
        val blurred = boxFilter(radius = 1)
        val out = IntArray(data.size)
        for (i in data.indices) {
            val detail = data[i] - blurred.data[i]
            out[i] = (data[i] + amount * detail).roundToInt().coerceIn(0, 255)
        }
        return GrayImage(width, height, out)
    }

    /**
     * 5. Bradley integral-image adaptive thresholding + automatic dark-background inversion
     * so white-on-dark UI/signs normalize to dark-text-on-light-background for OCR engines.
     */
    fun adaptiveThresholdBradley(thresholdBias: Float = 0.14f): Pair<GrayImage, Boolean> {
        val darkRatio = countDarkPixelsRatio()
        val working = if (darkRatio > 0.60f) invert() else this
        val inverted = darkRatio > 0.60f

        val radius = (min(working.width, working.height) / 24).coerceIn(8, 32)
        val integral = working.computeIntegralImage()
        val out = IntArray(working.data.size)

        for (y in 0 until working.height) {
            val y1 = max(0, y - radius)
            val y2 = min(working.height - 1, y + radius)
            val row = y * working.width
            for (x in 0 until working.width) {
                val x1 = max(0, x - radius)
                val x2 = min(working.width - 1, x + radius)
                val area = (x2 - x1 + 1) * (y2 - y1 + 1)
                val sum = queryIntegral(integral, working.width, x1, y1, x2, y2)
                val pixel = working.data[row + x]
                out[row + x] = if (pixel * area < sum * (1f - thresholdBias)) 0 else 255
            }
        }
        return GrayImage(working.width, working.height, out) to inverted
    }

    fun invert(): GrayImage {
        val out = IntArray(data.size) { 255 - data[it] }
        return GrayImage(width, height, out)
    }

    /**
     * 1. Automatic orientation skew estimation via horizontal projection profile variance
     * across candidate angles in `[-12°, +12°]`.
     */
    fun estimateSkewAngleDegrees(): Float {
        if (width < 32 || height < 32) return 0f
        // Downsample for fast skew estimation on large bitmaps.
        val scale = (320f / max(width, height)).coerceAtMost(1f)
        val sample = if (scale < 0.9f) {
            upscaleBilinear(
                targetWidth = max(16, (width * scale).roundToInt()),
                targetHeight = max(16, (height * scale).roundToInt()),
            )
        } else {
            this
        }

        val (binary, _) = sample.adaptiveThresholdBradley()
        var bestAngle = 0f
        var bestScore = -1.0

        var angle = -12f
        while (angle <= 12f) {
            val score = projectionVarianceScore(binary, angle)
            if (score > bestScore) {
                bestScore = score
                bestAngle = angle
            }
            angle += 1.0f
        }

        // Fine search around best coarse angle (+/- 0.75° in 0.25° steps)
        var fine = bestAngle - 0.75f
        while (fine <= bestAngle + 0.75f) {
            val score = projectionVarianceScore(binary, fine)
            if (score > bestScore) {
                bestScore = score
                bestAngle = fine
            }
            fine += 0.25f
        }

        return if (abs(bestAngle) < 0.5f) 0f else bestAngle
    }

    fun rotateBilinear(angleDegrees: Float, fillValue: Int = 255): GrayImage {
        if (abs(angleDegrees) < 0.25f) return copy()
        val rad = -angleDegrees * PI / 180.0
        val cosA = cos(rad)
        val sinA = sin(rad)
        val cx = (width - 1) / 2.0
        val cy = (height - 1) / 2.0

        val out = IntArray(data.size)
        for (y in 0 until height) {
            val dy = y - cy
            val row = y * width
            for (x in 0 until width) {
                val dx = x - cx
                val sx = (dx * cosA - dy * sinA + cx).toFloat()
                val sy = (dx * sinA + dy * cosA + cy).toFloat()
                out[row + x] = sampleBilinear(sx, sy, fillValue)
            }
        }
        return GrayImage(width, height, out)
    }

    /**
     * 7. Safe bilinear upscaling for low-resolution or small-text regions.
     */
    fun upscaleBilinear(targetWidth: Int, targetHeight: Int): GrayImage {
        val tw = targetWidth.coerceAtLeast(1)
        val th = targetHeight.coerceAtLeast(1)
        if (tw == width && th == height) return copy()
        val out = IntArray(tw * th)
        val scaleX = width.toFloat() / tw
        val scaleY = height.toFloat() / th
        for (y in 0 until th) {
            val sy = ((y + 0.5f) * scaleY - 0.5f).coerceIn(0f, (height - 1).toFloat())
            val row = y * tw
            for (x in 0 until tw) {
                val sx = ((x + 0.5f) * scaleX - 0.5f).coerceIn(0f, (width - 1).toFloat())
                out[row + x] = sampleBilinear(sx, sy, 255)
            }
        }
        return GrayImage(tw, th, out)
    }

    /**
     * 2. Perspective correction: estimates trapezoidal document boundary tilt via outer-band
     * foreground transitions; applies bilinear quadrilateral warp only when strong non-rectangular
     * slant is detected.
     */
    fun detectAndCorrectPerspective(): Pair<GrayImage, Boolean> {
        if (width < 100 || height < 100) return this to false
        val edgeThreshold = 38
        val topLeft = findCornerEdge(0, width / 3, 0, height / 3, edgeThreshold, preferTop = true, preferLeft = true)
        val topRight = findCornerEdge((2 * width) / 3, width, 0, height / 3, edgeThreshold, preferTop = true, preferLeft = false)
        val botLeft = findCornerEdge(0, width / 3, (2 * height) / 3, height, edgeThreshold, preferTop = false, preferLeft = true)
        val botRight = findCornerEdge((2 * width) / 3, width, (2 * height) / 3, height, edgeThreshold, preferTop = false, preferLeft = false)

        if (topLeft == null || topRight == null || botLeft == null || botRight == null) {
            return this to false
        }

        val topWidth = topRight.first - topLeft.first
        val botWidth = botRight.first - botLeft.first
        val leftHeight = botLeft.second - topLeft.second
        val rightHeight = botRight.second - topRight.second
        if (topWidth < width * 0.45f || botWidth < width * 0.45f ||
            leftHeight < height * 0.45f || rightHeight < height * 0.45f
        ) {
            return this to false
        }

        val widthSkew = abs(topWidth - botWidth) / width.toFloat()
        val heightSkew = abs(leftHeight - rightHeight) / height.toFloat()
        // Only warp when meaningful trapezoidal perspective distortion exists (> 6%).
        if (widthSkew < 0.06f && heightSkew < 0.06f) {
            return this to false
        }

        val out = IntArray(width * height)
        for (y in 0 until height) {
            val v = y.toFloat() / (height - 1)
            val leftX = topLeft.first * (1f - v) + botLeft.first * v
            val leftY = topLeft.second * (1f - v) + botLeft.second * v
            val rightX = topRight.first * (1f - v) + botRight.first * v
            val rightY = topRight.second * (1f - v) + botRight.second * v
            val row = y * width
            for (x in 0 until width) {
                val u = x.toFloat() / (width - 1)
                val sx = leftX * (1f - u) + rightX * u
                val sy = leftY * (1f - u) + rightY * u
                out[row + x] = sampleBilinear(sx, sy, 255)
            }
        }
        return GrayImage(width, height, out) to true
    }

    /**
     * 10 & 12. Detects multi-column gutters via vertical ink-density projection valleys.
     */
    fun detectColumnBounds(): List<IntRange> {
        if (width < 40 || height < 20) return listOf(0 until width)
        val colInk = IntArray(width)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                if (data[row + x] < 128) colInk[x]++
            }
        }
        val minInkThreshold = max(1, (height * 0.008f).roundToInt())
        val minGutterWidth = max(12, (width * 0.035f).roundToInt())

        val gutters = mutableListOf<IntRange>()
        var gutterStart = -1
        for (x in 0 until width) {
            if (colInk[x] <= minInkThreshold) {
                if (gutterStart == -1) gutterStart = x
            } else if (gutterStart != -1) {
                if (x - gutterStart >= minGutterWidth && gutterStart > width * 0.12f && x < width * 0.88f) {
                    gutters += gutterStart until x
                }
                gutterStart = -1
            }
        }

        if (gutters.isEmpty()) return listOf(0 until width)

        val columns = mutableListOf<IntRange>()
        var cursor = 0
        for (gutter in gutters) {
            val mid = (gutter.first + gutter.last) / 2
            if (mid - cursor > width * 0.12f) {
                columns += cursor until mid
                cursor = mid
            }
        }
        if (width - cursor > width * 0.12f) {
            columns += cursor until width
        }
        return if (columns.isEmpty()) listOf(0 until width) else columns
    }

    /**
     * Estimates median foreground stroke/line height to guide adaptive upscaling for small text.
     */
    fun estimateMedianTextLineHeight(): Int {
        val rowInk = IntArray(height)
        for (y in 0 until height) {
            val row = y * width
            var count = 0
            for (x in 0 until width) {
                if (data[row + x] < 140) count++
            }
            rowInk[y] = count
        }
        val activeThreshold = max(2, (width * 0.01f).roundToInt())
        val heights = mutableListOf<Int>()
        var run = 0
        for (y in 0 until height) {
            if (rowInk[y] >= activeThreshold) {
                run++
            } else if (run > 0) {
                if (run >= 4) heights += run
                run = 0
            }
        }
        if (run >= 4) heights += run
        if (heights.isEmpty()) return 24
        heights.sort()
        return heights[heights.size / 2]
    }

    private fun countDarkPixelsRatio(): Float {
        var dark = 0
        for (v in data) {
            if (v < 110) dark++
        }
        return dark.toFloat() / data.size
    }

    private fun boxFilter(radius: Int): GrayImage {
        val integral = computeIntegralImage()
        val out = IntArray(data.size)
        for (y in 0 until height) {
            val y1 = max(0, y - radius)
            val y2 = min(height - 1, y + radius)
            val row = y * width
            for (x in 0 until width) {
                val x1 = max(0, x - radius)
                val x2 = min(width - 1, x + radius)
                val area = (x2 - x1 + 1) * (y2 - y1 + 1)
                out[row + x] = (queryIntegral(integral, width, x1, y1, x2, y2) / area)
                    .toInt()
                    .coerceIn(0, 255)
            }
        }
        return GrayImage(width, height, out)
    }

    private fun computeIntegralImage(): LongArray {
        val integral = LongArray((width + 1) * (height + 1))
        val iw = width + 1
        for (y in 1..height) {
            var rowSum = 0L
            val srcRow = (y - 1) * width
            val dstRow = y * iw
            val prevRow = (y - 1) * iw
            for (x in 1..width) {
                rowSum += data[srcRow + x - 1]
                integral[dstRow + x] = integral[prevRow + x] + rowSum
            }
        }
        return integral
    }

    private fun queryIntegral(integral: LongArray, w: Int, x1: Int, y1: Int, x2: Int, y2: Int): Long {
        val iw = w + 1
        return integral[(y2 + 1) * iw + (x2 + 1)] -
            integral[y1 * iw + (x2 + 1)] -
            integral[(y2 + 1) * iw + x1] +
            integral[y1 * iw + x1]
    }

    private fun projectionVarianceScore(binary: GrayImage, angleDeg: Float): Double {
        val rad = angleDeg * PI / 180.0
        val cosA = cos(rad)
        val sinA = sin(rad)
        val cx = binary.width / 2.0
        val cy = binary.height / 2.0
        val rowCounts = IntArray(binary.height)
        for (y in 0 until binary.height step 2) {
            for (x in 0 until binary.width step 2) {
                if (binary.get(x, y) < 128) {
                    val ry = (-(x - cx) * sinA + (y - cy) * cosA + cy).roundToInt()
                    if (ry in 0 until binary.height) {
                        rowCounts[ry]++
                    }
                }
            }
        }
        var sum = 0.0
        var sumSq = 0.0
        for (c in rowCounts) {
            sum += c
            sumSq += c.toDouble() * c
        }
        val mean = sum / rowCounts.size
        return (sumSq / rowCounts.size) - (mean * mean)
    }

    private fun findCornerEdge(
        xStart: Int,
        xEnd: Int,
        yStart: Int,
        yEnd: Int,
        edgeThreshold: Int,
        preferTop: Boolean,
        preferLeft: Boolean,
    ): Pair<Float, Float>? {
        val yRange = if (preferTop) yStart until yEnd else (yEnd - 1) downTo yStart
        val xRange = if (preferLeft) xStart until xEnd else (xEnd - 1) downTo xStart
        for (y in yRange) {
            for (x in xRange) {
                val gx = abs(get(x + 1, y) - get(x - 1, y))
                val gy = abs(get(x, y + 1) - get(x, y - 1))
                if (gx + gy > edgeThreshold * 2) {
                    return x.toFloat() to y.toFloat()
                }
            }
        }
        return null
    }

    private fun sampleBilinear(sx: Float, sy: Float, fillValue: Int): Int {
        if (sx < 0f || sy < 0f || sx > width - 1 || sy > height - 1) {
            return fillValue
        }
        val x0 = sx.toInt().coerceIn(0, width - 1)
        val y0 = sy.toInt().coerceIn(0, height - 1)
        val x1 = min(width - 1, x0 + 1)
        val y1 = min(height - 1, y0 + 1)
        val wx = sx - x0
        val wy = sy - y0

        val v00 = data[y0 * width + x0]
        val v10 = data[y0 * width + x1]
        val v01 = data[y1 * width + x0]
        val v11 = data[y1 * width + x1]

        val top = v00 * (1f - wx) + v10 * wx
        val bot = v01 * (1f - wx) + v11 * wx
        return (top * (1f - wy) + bot * wy).roundToInt().coerceIn(0, 255)
    }
}
