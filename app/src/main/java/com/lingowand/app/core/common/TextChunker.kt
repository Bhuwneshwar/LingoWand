package com.lingowand.app.core.common

/**
 * Splits long input text into bounded chunks while preserving paragraph breaks,
 * line breaks, and original segment ordering for offline translation engines.
 */
object TextChunker {

    data class TextSegment(
        val text: String,
        val trailingSeparator: String,
    )

    /**
     * Breaks [input] into segments whose text length stays within [maxChunkChars]
     * whenever possible, keeping paragraph and line separators intact.
     */
    fun segmentParagraphs(
        input: String,
        maxChunkChars: Int = 800,
    ): List<TextSegment> {
        require(maxChunkChars > 0) { "maxChunkChars must be positive" }
        if (input.isEmpty()) return emptyList()

        val normalized = input.replace("\r\n", "\n")
        val lines = normalized.split("\n")
        val result = mutableListOf<TextSegment>()

        lines.forEachIndexed { index, line ->
            val separator = if (index < lines.lastIndex) "\n" else ""
            if (line.isEmpty()) {
                result += TextSegment(text = "", trailingSeparator = separator)
            } else if (line.length <= maxChunkChars) {
                result += TextSegment(text = line, trailingSeparator = separator)
            } else {
                val pieces = splitLongLine(line, maxChunkChars)
                pieces.forEachIndexed { pieceIndex, piece ->
                    val pieceSeparator = if (pieceIndex == pieces.lastIndex) separator else " "
                    result += TextSegment(text = piece, trailingSeparator = pieceSeparator)
                }
            }
        }
        return result
    }

    /**
     * Reconstructs translated segments back into a single string with preserved line/paragraph breaks.
     */
    fun joinSegments(segments: List<TextSegment>): String =
        buildString {
            for (segment in segments) {
                append(segment.text)
                append(segment.trailingSeparator)
            }
        }

    private fun splitLongLine(line: String, maxChunkChars: Int): List<String> {
        val pieces = mutableListOf<String>()
        var start = 0
        while (start < line.length) {
            val maxEnd = (start + maxChunkChars).coerceAtMost(line.length)
            if (maxEnd == line.length) {
                pieces += line.substring(start).trimStart()
                break
            }

            // Prefer splitting at sentence punctuation, then whitespace.
            val window = line.substring(start, maxEnd)
            val sentenceBreak = window.lastIndexOfAny(charArrayOf('.', '?', '!', '।', ';'))
            val splitOffset = when {
                sentenceBreak >= maxChunkChars / 2 -> sentenceBreak + 1
                else -> {
                    val spaceBreak = window.lastIndexOf(' ')
                    if (spaceBreak > 0) spaceBreak else maxChunkChars
                }
            }
            val chunk = line.substring(start, start + splitOffset).trim()
            if (chunk.isNotEmpty()) {
                pieces += chunk
            }
            start += splitOffset
            while (start < line.length && line[start] == ' ') {
                start++
            }
        }
        return pieces
    }
}
