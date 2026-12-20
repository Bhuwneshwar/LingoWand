package com.lingowand.app.data.ocr

/**
 * Standard OCR evaluation metrics: Character Error Rate (CER) and Word Error Rate (WER)
 * computed via Levenshtein edit distance against ground-truth text.
 */
object OcrQualityMetrics {

    fun computeCer(reference: String, hypothesis: String): Double {
        val ref = reference.trim()
        val hyp = hypothesis.trim()
        if (ref.isEmpty()) return if (hyp.isEmpty()) 0.0 else 1.0
        val dist = levenshtein(ref.toList(), hyp.toList())
        return dist.toDouble() / ref.length
    }

    fun computeWer(reference: String, hypothesis: String): Double {
        val refWords = reference.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val hypWords = hypothesis.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (refWords.isEmpty()) return if (hypWords.isEmpty()) 0.0 else 1.0
        val dist = levenshtein(refWords, hypWords)
        return dist.toDouble() / refWords.size
    }

    private fun <T> levenshtein(a: List<T>, b: List<T>): Int {
        if (a.isEmpty()) return b.size
        if (b.isEmpty()) return a.size
        var prev = IntArray(b.size + 1) { it }
        var curr = IntArray(b.size + 1)
        for (i in 1..a.size) {
            curr[0] = i
            for (j in 1..b.size) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(
                    curr[j - 1] + 1,
                    prev[j] + 1,
                    prev[j - 1] + cost,
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.size]
    }
}
