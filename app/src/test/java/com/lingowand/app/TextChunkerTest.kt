package com.lingowand.app

import com.lingowand.app.core.common.TextChunker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TextChunkerTest {

    @Test
    fun preservesParagraphBreaksAndLineBreaks() {
        val input = "First line.\nSecond line.\n\nSecond paragraph."
        val segments = TextChunker.segmentParagraphs(input, maxChunkChars = 500)
        val reconstructed = TextChunker.joinSegments(segments)
        assertEquals(input, reconstructed)
    }

    @Test
    fun splitsLongParagraphWithinMaxChunkBound() {
        val input = "Sentence one is fairly long. Sentence two is also quite long. Sentence three ends here."
        val segments = TextChunker.segmentParagraphs(input, maxChunkChars = 40)
        assertTrue(segments.size >= 2)
        assertEquals(input, TextChunker.joinSegments(segments))
    }
}
