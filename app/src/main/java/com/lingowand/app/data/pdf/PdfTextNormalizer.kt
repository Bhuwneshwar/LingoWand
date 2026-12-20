package com.lingowand.app.data.pdf

/**
 * Pure-Kotlin PDF paragraph normalizer that restores broken line wraps and hyphenated words
 * while preserving genuine paragraph boundaries.
 */
object PdfTextNormalizer {

    fun normalizeParagraphs(rawText: String): String {
        if (rawText.isBlank()) return ""
        val lines = rawText.replace("\r\n", "\n").lines()
        val paragraphs = mutableListOf<String>()
        val current = StringBuilder()

        for (rawLine in lines) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                if (current.isNotEmpty()) {
                    paragraphs += current.toString().trim()
                    current.clear()
                }
                continue
            }

            if (current.isEmpty()) {
                current.append(trimmed)
            } else {
                val prev = current.toString()
                if (prev.endsWith("-") && prev.length >= 2 && prev[prev.length - 2].isLetter()) {
                    current.deleteCharAt(current.length - 1)
                    current.append(trimmed)
                } else if (prev.endsWith(".") || prev.endsWith("?") || prev.endsWith("!") || prev.endsWith("।")) {
                    current.append('\n').append(trimmed)
                } else {
                    current.append(' ').append(trimmed)
                }
            }
        }
        if (current.isNotEmpty()) {
            paragraphs += current.toString().trim()
        }
        return paragraphs.joinToString("\n\n")
    }

    fun formatExportDocument(
        documentTitle: String,
        pages: List<Pair<Int, String>>,
    ): String = buildString {
        appendLine("LingoWand Offline PDF Translation")
        appendLine("Document: $documentTitle")
        appendLine("=".repeat(40))
        for ((pageNum, text) in pages) {
            appendLine()
            appendLine("--- Page $pageNum ---")
            appendLine(text)
        }
    }.trim()
}
