package com.lingowand.app.data.ocr.preprocessing

import com.lingowand.app.domain.models.OcrBlock
import com.lingowand.app.domain.models.OcrBoundingBox
import com.lingowand.app.domain.models.OcrLine
import com.lingowand.app.domain.models.ScriptFamily
import kotlin.math.max
import kotlin.math.min

/**
 * 14. Mixed-language Unicode script classifier for recognized text segments.
 */
object ScriptClassifier {

    fun classify(text: String): ScriptFamily {
        var latin = 0
        var devanagari = 0
        var bengali = 0
        var odia = 0
        for (ch in text) {
            when (ch) {
                in 'A'..'Z', in 'a'..'z', in '\u00C0'..'\u024F' -> latin++
                in '\u0900'..'\u097F' -> devanagari++
                in '\u0980'..'\u09FF' -> bengali++
                in '\u0B00'..'\u0B7F' -> odia++
            }
        }
        val maxCount = maxOf(latin, devanagari, bengali, odia)
        if (maxCount == 0) return ScriptFamily.OTHER
        return when (maxCount) {
            devanagari -> ScriptFamily.DEVANAGARI
            bengali -> ScriptFamily.BENGALI
            odia -> ScriptFamily.ODIA
            latin -> ScriptFamily.LATIN
            else -> ScriptFamily.OTHER
        }
    }

    fun detectLanguageCodes(text: String): List<String> {
        val detected = linkedSetOf<String>()
        for (ch in text) {
            when (ch) {
                in 'A'..'Z', in 'a'..'z' -> detected += "en"
                in '\u0900'..'\u097F' -> detected += "hi"
                in '\u0980'..'\u09FF' -> detected += "bn"
                in '\u0B00'..'\u0B7F' -> detected += "or"
            }
        }
        return detected.toList()
    }
}

/**
 * 11, 12, 13. Reconstructs paragraphs, separates multi-column layouts using detected vertical
 * gutters, and restores top-to-bottom column-major reading order.
 */
object LayoutReconstructor {

    fun reconstructBlocks(
        lines: List<OcrLine>,
        columnBounds: List<IntRange>,
    ): List<OcrBlock> {
        if (lines.isEmpty()) return emptyList()

        val cols = if (columnBounds.isEmpty()) listOf(0..Int.MAX_VALUE) else columnBounds

        // Assign each line to the column containing its horizontal center.
        val groupedByColumn = lines.groupBy { line ->
            val cx = line.box.centerX.toInt()
            val idx = cols.indexOfFirst { cx in it }
            if (idx >= 0) idx else 0
        }

        val blocks = mutableListOf<OcrBlock>()
        var readingOrder = 0

        for (colIndex in groupedByColumn.keys.sorted()) {
            val colLines = groupedByColumn[colIndex].orEmpty()
                .sortedWith(compareBy<OcrLine> { it.box.top }.thenBy { it.box.left })

            if (colLines.isEmpty()) continue

            val paragraphs = mutableListOf<MutableList<OcrLine>>()
            var currentPara = mutableListOf(colLines.first())

            for (i in 1 until colLines.size) {
                val prev = currentPara.last()
                val curr = colLines[i]

                val avgLineHeight = max(12f, (prev.box.height + curr.box.height) / 2f)
                val verticalGap = curr.box.top - prev.box.bottom
                val sameLine = verticalGap < -avgLineHeight * 0.45f
                val largeParagraphGap = verticalGap > avgLineHeight * 0.9f
                val significantIndentShift = (curr.box.left - prev.box.left) > avgLineHeight * 1.4f && verticalGap > 0

                if (!sameLine && (largeParagraphGap || significantIndentShift)) {
                    paragraphs += currentPara
                    currentPara = mutableListOf(curr)
                } else {
                    currentPara += curr
                }
            }
            paragraphs += currentPara

            for (paraLines in paragraphs) {
                val mergedLines = mergeSameRowFragments(paraLines)
                val box = unionBox(mergedLines.map { it.box })
                val text = mergedLines.joinToString(separator = "\n") { it.text.trim() }.trim()
                if (text.isEmpty()) continue

                val confValues = mergedLines.mapNotNull { it.confidence }
                val meanConf = if (confValues.isNotEmpty()) confValues.average().toFloat() else null

                blocks += OcrBlock(
                    id = "blk_${colIndex}_${readingOrder}",
                    text = text,
                    lines = mergedLines,
                    box = box,
                    columnIndex = colIndex,
                    readingOrder = readingOrder++,
                    confidence = meanConf,
                    detectedScript = ScriptClassifier.classify(text),
                )
            }
        }
        return blocks
    }

    private fun mergeSameRowFragments(lines: List<OcrLine>): List<OcrLine> {
        if (lines.size <= 1) return lines
        val sorted = lines.sortedWith(compareBy<OcrLine> { it.box.top }.thenBy { it.box.left })
        val merged = mutableListOf<OcrLine>()
        var current = sorted.first()

        for (i in 1 until sorted.size) {
            val next = sorted[i]
            val overlapY = min(current.box.bottom, next.box.bottom) - max(current.box.top, next.box.top)
            val minH = max(1, min(current.box.height, next.box.height))
            // Only join fragments on the same horizontal row if they are close horizontally (not separate columns).
            val horizontalGap = next.box.left - current.box.right
            val sameRow = overlapY > minH * 0.5f && horizontalGap in (-minH)..(minH * 4)

            if (sameRow) {
                val combinedText = "${current.text.trim()} ${next.text.trim()}"
                val combinedWords = current.words + next.words
                val confs = listOfNotNull(current.confidence, next.confidence)
                current = OcrLine(
                    text = combinedText,
                    words = combinedWords,
                    box = unionBox(listOf(current.box, next.box)),
                    confidence = if (confs.isNotEmpty()) confs.average().toFloat() else null,
                    detectedScript = ScriptClassifier.classify(combinedText),
                )
            } else {
                merged += current
                current = next
            }
        }
        merged += current
        return merged
    }

    private fun unionBox(boxes: List<OcrBoundingBox>): OcrBoundingBox {
        var left = Int.MAX_VALUE
        var top = Int.MAX_VALUE
        var right = Int.MIN_VALUE
        var bottom = Int.MIN_VALUE
        for (b in boxes) {
            left = min(left, b.left)
            top = min(top, b.top)
            right = max(right, b.right)
            bottom = max(bottom, b.bottom)
        }
        return OcrBoundingBox(left, top, right, bottom)
    }
}
