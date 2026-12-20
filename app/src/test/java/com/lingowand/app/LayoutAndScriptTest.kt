package com.lingowand.app

import com.lingowand.app.data.ocr.preprocessing.LayoutReconstructor
import com.lingowand.app.data.ocr.preprocessing.ScriptClassifier
import com.lingowand.app.domain.models.OcrBoundingBox
import com.lingowand.app.domain.models.OcrLine
import com.lingowand.app.domain.models.ScriptFamily
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutAndScriptTest {

    @Test
    fun reconstructsMultiColumnReadingOrderWithoutCrossMergingColumns() {
        val col1Line1 = OcrLine("Left top", emptyList(), OcrBoundingBox(10, 10, 90, 26), 0.9f, ScriptFamily.LATIN)
        val col2Line1 = OcrLine("Right top", emptyList(), OcrBoundingBox(120, 10, 200, 26), 0.9f, ScriptFamily.LATIN)
        val col1Line2 = OcrLine("Left bottom", emptyList(), OcrBoundingBox(10, 34, 90, 50), 0.9f, ScriptFamily.LATIN)
        val col2Line2 = OcrLine("Right bottom", emptyList(), OcrBoundingBox(120, 34, 200, 50), 0.9f, ScriptFamily.LATIN)

        val blocks = LayoutReconstructor.reconstructBlocks(
            lines = listOf(col2Line1, col1Line2, col1Line1, col2Line2),
            columnBounds = listOf(0..105, 106..220),
        )

        assertEquals(2, blocks.size)
        assertEquals(0, blocks[0].columnIndex)
        assertEquals("Left top\nLeft bottom", blocks[0].text)
        assertEquals(1, blocks[1].columnIndex)
        assertEquals("Right top\nRight bottom", blocks[1].text)
    }

    @Test
    fun detectsMixedScriptsAcrossPriorityLanguages() {
        assertEquals(ScriptFamily.LATIN, ScriptClassifier.classify("Offline OCR"))
        assertEquals(ScriptFamily.DEVANAGARI, ScriptClassifier.classify("नमस्ते भारत"))
        assertEquals(ScriptFamily.BENGALI, ScriptClassifier.classify("নমস্কার বাংলা"))
        assertEquals(ScriptFamily.ODIA, ScriptClassifier.classify("ନମସ୍କାର ଓଡ଼ିଶା"))

        val detected = ScriptClassifier.detectLanguageCodes("Hello नमस्ते নমস্কার ନମସ୍କାର")
        assertTrue(detected.containsAll(listOf("en", "hi", "bn", "or")))
    }
}
