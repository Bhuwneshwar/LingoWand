package com.lingowand.app

import com.lingowand.app.domain.models.OcrBlock
import com.lingowand.app.domain.models.OcrBoundingBox
import com.lingowand.app.domain.models.ScriptFamily
import com.lingowand.app.features.image.ImageOcrRegionHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class ImageOcrRegionHelperTest {

    @Test
    fun extractsOnlySelectedParagraphsInReadingOrder() {
        val box = OcrBoundingBox(0, 0, 50, 20)
        val b1 = OcrBlock("b1", "First paragraph", emptyList(), box, 0, 0, 0.9f, ScriptFamily.LATIN)
        val b2 = OcrBlock("b2", "Second paragraph", emptyList(), box, 0, 1, 0.9f, ScriptFamily.LATIN)
        val b3 = OcrBlock("b3", "Third paragraph", emptyList(), box, 1, 2, 0.9f, ScriptFamily.LATIN)

        val selected = ImageOcrRegionHelper.textForSelectedBlocks(
            blocks = listOf(b3, b1, b2),
            selectedBlockIds = setOf("b3", "b1"),
            fallbackFullText = "Edited full text",
        )
        assertEquals("First paragraph\n\nThird paragraph", selected)
    }

    @Test
    fun replacesUncertainWordWithoutCorruptingSurroundingText() {
        val updated = ImageOcrRegionHelper.replaceUncertainToken(
            text = "Offline trnslator works well",
            targetWord = "trnslator",
            replacement = "translator",
        )
        assertEquals("Offline translator works well", updated)
    }
}
