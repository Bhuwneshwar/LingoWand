package com.lingowand.app

import com.lingowand.app.services.PixelRect
import com.lingowand.app.services.ScreenTextExtractor
import com.lingowand.app.services.ScreenTextNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ScreenTextExtractorTest {

    @Test
    fun excludesPasswordFieldsInvisibleNodesAndOwnOverlayPackage() {
        val nodes = listOf(
            ScreenTextNode("Secret123", 10, 10, 200, 50, isPassword = true, isVisible = true, packageName = "com.example"),
            ScreenTextNode("Hidden", 10, 60, 200, 100, isPassword = false, isVisible = false, packageName = "com.example"),
            ScreenTextNode("LingoWand", 10, 110, 200, 150, isPassword = false, isVisible = true, packageName = "com.lingowand.app"),
            ScreenTextNode("Hello friend", 10, 160, 200, 200, isPassword = false, isVisible = true, packageName = "com.example"),
        )

        val result = ScreenTextExtractor.extractReadableText(
            nodes = nodes,
            regionPx = null,
            excludedPackage = "com.lingowand.app",
        )
        assertEquals("Hello friend", result)
        assertFalse(result.contains("Secret123"))
    }

    @Test
    fun filtersBySelectedRegionAndRestoresReadingOrderWithDedup() {
        val nodes = listOf(
            ScreenTextNode("Second line", 10, 260, 300, 300, isPassword = false, isVisible = true, packageName = "com.chat"),
            ScreenTextNode("First line", 10, 210, 300, 250, isPassword = false, isVisible = true, packageName = "com.chat"),
            ScreenTextNode("First line", 10, 210, 300, 250, isPassword = false, isVisible = true, packageName = "com.chat"),
            ScreenTextNode("Outside region", 10, 800, 300, 840, isPassword = false, isVisible = true, packageName = "com.chat"),
        )

        val result = ScreenTextExtractor.extractReadableText(
            nodes = nodes,
            regionPx = PixelRect(left = 0, top = 200, width = 350, height = 150),
            excludedPackage = "com.lingowand.app",
        )
        assertEquals("First line\nSecond line", result)
    }
}
