package com.lingowand.app

import com.lingowand.app.data.ocr.preprocessing.GrayImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ImagePreprocessingTest {

    @Test
    fun blurDetectionDistinguishesSharpAndBlurryImages() {
        val sharp = GrayImage(64, 64, IntArray(64 * 64) { 240 })
        for (y in 20..44) {
            for (x in 16..48 step 6) {
                sharp.set(x, y, 20)
                sharp.set(x + 1, y, 20)
            }
        }
        val blurry = sharp.denoiseEdgePreserving().denoiseEdgePreserving().denoiseEdgePreserving()
        assertTrue(sharp.computeLaplacianVariance() > blurry.computeLaplacianVariance())
    }

    @Test
    fun adaptiveThresholdInvertsDarkBackground() {
        val darkBg = GrayImage(64, 64, IntArray(64 * 64) { 20 })
        for (y in 26..34) {
            for (x in 14..50) {
                darkBg.set(x, y, 235)
            }
        }
        val (binary, inverted) = darkBg.adaptiveThresholdBradley()
        assertTrue(inverted)
        // Background should now be white (255) and text stroke black (0).
        assertEquals(255, binary.get(4, 4))
        assertEquals(0, binary.get(32, 30))
    }

    @Test
    fun detectsTwoColumnGutterCorrectly() {
        val img = GrayImage(200, 100, IntArray(200 * 100) { 255 })
        // Column 1 ink: x in 15..80
        for (y in 10..85 step 8) {
            for (x in 15..80) img.set(x, y, 20)
        }
        // Column 2 ink: x in 120..185 (clear gutter 81..119)
        for (y in 10..85 step 8) {
            for (x in 120..185) img.set(x, y, 20)
        }

        val columns = img.detectColumnBounds()
        assertEquals(2, columns.size)
        assertTrue(50 in columns[0])
        assertTrue(150 in columns[1])
        assertFalse(150 in columns[0])
    }

    @Test
    fun upscalingIncreasesResolutionForSmallText() {
        val small = GrayImage(40, 20, IntArray(40 * 20) { 200 })
        val upscaled = small.upscaleBilinear(80, 40)
        assertEquals(80, upscaled.width)
        assertEquals(40, upscaled.height)
    }

    @Test
    fun shadowNormalizationReducesIlluminationGradient() {
        val uneven = GrayImage(120, 80)
        for (y in 0 until 80) {
            for (x in 0 until 120) {
                val bg = 70 + (x * 160) / 120
                val isText = (y in 35..41 && x in 20..100)
                uneven.set(x, y, if (isText) (bg * 0.25).toInt() else bg)
            }
        }
        val normalized = uneven.normalizeShadowAndGlare()
        val leftBg = normalized.get(10, 10)
        val rightBg = normalized.get(110, 10)
        assertTrue(abs(leftBg - rightBg) < 35)
    }
}
