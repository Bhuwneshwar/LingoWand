package com.lingowand.app

import com.lingowand.app.services.NormalizedScreenRegion
import com.lingowand.app.services.ScreenRegionCropMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FloatingWandRegionMathTest {

    @Test
    fun clampsAndConvertsNormalizedRegionToPixelRect() {
        val rect = ScreenRegionCropMath.toPixelRect(
            region = NormalizedScreenRegion(left = 0.25f, top = 0.5f, right = 0.75f, bottom = 0.9f),
            bitmapWidth = 1000,
            bitmapHeight = 2000,
        )
        assertEquals(250, rect.left)
        assertEquals(1000, rect.top)
        assertEquals(500, rect.width)
        assertEquals(800, rect.height)
    }

    @Test
    fun detectsUniformBlackProtectedFramesWithoutFalsePositives() {
        val allBlack = IntArray(16) { 0xFF000000.toInt() }
        assertTrue(ScreenRegionCropMath.isUniformBlackFrame(allBlack))

        val normalContent = IntArray(16) { 0xFF000000.toInt() }
        normalContent[5] = 0xFFE2E8F0.toInt()
        assertFalse(ScreenRegionCropMath.isUniformBlackFrame(normalContent))
    }
}
