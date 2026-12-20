package com.lingowand.app.features.voice

/**
 * Splits translated text into bounded sentences/clauses so TextToSpeech playback can pause
 * and resume cleanly across utterances.
 */
object TtsSentenceSplitter {

    fun splitSentences(text: String): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()

        val result = mutableListOf<String>()
        val current = StringBuilder()

        for (ch in trimmed) {
            current.append(ch)
            if (ch == '.' || ch == '?' || ch == '!' || ch == '।' || ch == '\n') {
                val sentence = current.toString().trim()
                if (sentence.isNotEmpty()) {
                    result += sentence
                }
                current.clear()
            }
        }
        val tail = current.toString().trim()
        if (tail.isNotEmpty()) {
            result += tail
        }
        return result
    }
}
