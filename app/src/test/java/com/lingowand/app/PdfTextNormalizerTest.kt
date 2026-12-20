package com.lingowand.app

import com.lingowand.app.data.pdf.PdfTextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextNormalizerTest {

    @Test
    fun joinsBrokenHyphensAndPreservesParagraphBreaks() {
        val raw = "This is an off-\nline translator.\n\nSecond para-\ngraph starts here."
        val normalized = PdfTextNormalizer.normalizeParagraphs(raw)
        assertEquals("This is an offline translator.\n\nSecond paragraph starts here.", normalized)
    }

    @Test
    fun formatsExportDocumentWithPageHeaders() {
        val exported = PdfTextNormalizer.formatExportDocument(
            documentTitle = "notes.pdf",
            pages = listOf(1 to "Page one text", 2 to "Page two text"),
        )
        assertTrue(exported.contains("Document: notes.pdf"))
        assertTrue(exported.contains("--- Page 1 ---"))
        assertTrue(exported.contains("--- Page 2 ---"))
    }
}
