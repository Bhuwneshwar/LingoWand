package com.lingowand.app.data.ocr

import com.lingowand.app.domain.models.EngineOcrOutput
import com.lingowand.app.domain.models.OcrValidationReport
import com.lingowand.app.domain.models.UncertainWord
import kotlin.math.max

/**
 * Cross-checks OCR outputs from multiple compatible engines, flags uncertain words based on
 * real engine disagreements or low genuine recognition confidence, and never fabricates scores.
 */
object OcrResultValidator {

    private const val LOW_CONFIDENCE_THRESHOLD = 0.72f

    data class ValidatedSelection(
        val primaryOutput: EngineOcrOutput,
        val report: OcrValidationReport,
    )

    fun validate(outputs: List<EngineOcrOutput>): ValidatedSelection {
        require(outputs.isNotEmpty()) { "At least one EngineOcrOutput is required" }

        // Never silently discard text: if the top-ranked engine produced empty text while another
        // engine found text, promote the non-empty output as primary.
        val primary = outputs.firstOrNull { it.fullText.isNotBlank() } ?: outputs.first()
        val secondary = outputs.firstOrNull { it.engineId != primary.engineId && it.fullText.isNotBlank() }

        val uncertainWords = mutableListOf<UncertainWord>()
        val notes = mutableListOf<String>()

        // 1. Flag words with low genuine confidence from the primary engine.
        for (block in primary.blocks) {
            for (line in block.lines) {
                for (word in line.words) {
                    val conf = word.confidence
                    if (conf != null && conf < LOW_CONFIDENCE_THRESHOLD) {
                        uncertainWords += UncertainWord(
                            word = word.text,
                            blockId = block.id,
                            primaryEngine = primary.engineId,
                            secondaryEngine = secondary?.engineId,
                            alternatives = emptyList(),
                            confidence = conf,
                            reason = "Low recognition confidence (${(conf * 100).toInt()}%)",
                        )
                    }
                }
            }
        }

        // 2. Compare against secondary engine when available.
        var agreementRatio: Float? = null
        if (secondary != null) {
            val primaryTokens = tokenize(primary.fullText)
            val secondaryTokens = tokenize(secondary.fullText)
            val aligned = alignTokens(primaryTokens, secondaryTokens)

            var matches = 0
            for ((pTok, sTok) in aligned) {
                if (pTok != null && sTok != null && pTok == sTok) {
                    matches++
                } else if (pTok != null) {
                    val blockId = findBlockIdForToken(primary, pTok)
                    val existingIdx = uncertainWords.indexOfFirst { it.word == pTok && it.blockId == blockId }
                    val altList = listOfNotNull(sTok).distinct()
                    if (existingIdx >= 0) {
                        val existing = uncertainWords[existingIdx]
                        uncertainWords[existingIdx] = existing.copy(
                            alternatives = (existing.alternatives + altList).distinct(),
                            reason = "${existing.reason}; differs from ${secondary.engineId.displayName}",
                        )
                    } else {
                        uncertainWords += UncertainWord(
                            word = pTok,
                            blockId = blockId,
                            primaryEngine = primary.engineId,
                            secondaryEngine = secondary.engineId,
                            alternatives = altList,
                            confidence = null,
                            reason = "Disagreement with ${secondary.engineId.displayName}",
                        )
                    }
                }
            }
            val denom = max(primaryTokens.size, secondaryTokens.size).coerceAtLeast(1)
            agreementRatio = (matches.toFloat() / denom).coerceIn(0f, 1f)
            notes += "Cross-checked ${primary.engineId.displayName} vs ${secondary.engineId.displayName} (${(agreementRatio * 100).toInt()}% agreement)"
        } else {
            notes += "Single compatible engine used (${primary.engineId.displayName}); no secondary comparison available"
        }

        return ValidatedSelection(
            primaryOutput = primary,
            report = OcrValidationReport(
                agreementRatio = agreementRatio,
                uncertainWords = uncertainWords,
                engineOutputs = outputs,
                notes = notes,
            ),
        )
    }

    private fun tokenize(text: String): List<String> =
        text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    private fun findBlockIdForToken(output: EngineOcrOutput, token: String): String =
        output.blocks.firstOrNull { block ->
            block.text.contains(token)
        }?.id ?: output.blocks.firstOrNull()?.id.orEmpty()

    /**
     * Needleman-Wunsch token alignment to detect insertions, deletions, and substitutions
     * without cascading index misalignment.
     */
    private fun alignTokens(a: List<String>, b: List<String>): List<Pair<String?, String?>> {
        val n = a.size
        val m = b.size
        // Guard for extremely long documents to keep alignment O(1)-bounded in memory.
        if (n * m > 250_000) {
            val len = max(n, m)
            return (0 until len).map { idx -> a.getOrNull(idx) to b.getOrNull(idx) }
        }

        val dp = Array(n + 1) { IntArray(m + 1) }
        for (i in 0..n) dp[i][0] = i
        for (j in 0..m) dp[0][j] = j

        for (i in 1..n) {
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[i][j] = minOf(
                    dp[i - 1][j] + 1,
                    dp[i][j - 1] + 1,
                    dp[i - 1][j - 1] + cost,
                )
            }
        }

        val aligned = ArrayList<Pair<String?, String?>>(max(n, m))
        var i = n
        var j = m
        while (i > 0 || j > 0) {
            when {
                i > 0 && j > 0 && dp[i][j] == dp[i - 1][j - 1] + (if (a[i - 1] == b[j - 1]) 0 else 1) -> {
                    aligned += a[i - 1] to b[j - 1]
                    i--
                    j--
                }
                i > 0 && dp[i][j] == dp[i - 1][j] + 1 -> {
                    aligned += a[i - 1] to null
                    i--
                }
                else -> {
                    aligned += null to b[j - 1]
                    j--
                }
            }
        }
        return aligned.reversed()
    }
}
