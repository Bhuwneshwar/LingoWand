package com.lingowand.app.features.image

import com.lingowand.app.domain.models.OcrBlock

/**
 * Pure-Kotlin helper for building paragraph-selected OCR text and applying manual
 * uncertain-word replacements cleanly without losing formatting.
 */
object ImageOcrRegionHelper {

    fun textForSelectedBlocks(
        blocks: List<OcrBlock>,
        selectedBlockIds: Set<String>,
        fallbackFullText: String,
    ): String {
        if (blocks.isEmpty() || selectedBlockIds.isEmpty()) return fallbackFullText
        if (selectedBlockIds.size == blocks.size) return fallbackFullText
        val selected = blocks
            .filter { it.id in selectedBlockIds }
            .sortedBy { it.readingOrder }
        return if (selected.isEmpty()) {
            fallbackFullText
        } else {
            selected.joinToString("\n\n") { it.text }
        }
    }

    fun replaceUncertainToken(
        text: String,
        targetWord: String,
        replacement: String,
    ): String {
        if (targetWord.isEmpty()) return text
        val regex = Regex("(?<!\\S)${Regex.escape(targetWord)}(?!\\S)")
        return if (regex.containsMatchIn(text)) {
            regex.replaceFirst(text, Regex.escapeReplacement(replacement))
        } else {
            val idx = text.indexOf(targetWord)
            if (idx >= 0) {
                text.replaceRange(idx, idx + targetWord.length, replacement)
            } else {
                text
            }
        }
    }
}
