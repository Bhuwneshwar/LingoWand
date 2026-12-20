package com.lingowand.app.services

import kotlin.math.max
import kotlin.math.min

/**
 * Pure-Kotlin representation of an on-screen Accessibility node for testable filtering,
 * privacy exclusion, region intersection, and reading-order sorting.
 */
data class ScreenTextNode(
    val text: String,
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
    val isPassword: Boolean,
    val isVisible: Boolean,
    val packageName: String,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
}

object ScreenTextExtractor {

    /**
     * Filters out password fields, invisible nodes, and LingoWand's own overlay package,
     * optionally restricts to nodes overlapping [regionPx], orders top-to-bottom / left-to-right,
     * and suppresses consecutive duplicates.
     */
    fun extractReadableText(
        nodes: List<ScreenTextNode>,
        regionPx: PixelRect?,
        excludedPackage: String,
    ): String {
        if (nodes.isEmpty()) return ""

        val filtered = nodes.filter { node ->
            if (node.isPassword || !node.isVisible) return@filter false
            if (node.packageName == excludedPackage) return@filter false
            if (node.text.isBlank()) return@filter false
            if (node.width <= 0 || node.height <= 0) return@filter false

            if (regionPx == null) {
                true
            } else {
                intersectsWithMeaningfulOverlap(node, regionPx)
            }
        }

        if (filtered.isEmpty()) return ""

        val sorted = filtered.sortedWith(
            compareBy<ScreenTextNode> { it.top / 16 }.thenBy { it.left }.thenBy { it.top },
        )

        val deduplicated = mutableListOf<String>()
        for (node in sorted) {
            val cleaned = node.text.trim()
            if (cleaned.isEmpty()) continue
            if (deduplicated.lastOrNull() != cleaned) {
                deduplicated += cleaned
            }
        }
        return deduplicated.joinToString("\n")
    }

    private fun intersectsWithMeaningfulOverlap(node: ScreenTextNode, region: PixelRect): Boolean {
        val regRight = region.left + region.width
        val regBottom = region.top + region.height
        val interLeft = max(node.left, region.left)
        val interTop = max(node.top, region.top)
        val interRight = min(node.right, regRight)
        val interBottom = min(node.bottom, regBottom)

        if (interRight <= interLeft || interBottom <= interTop) return false

        val interArea = (interRight - interLeft).toLong() * (interBottom - interTop).toLong()
        val nodeArea = node.width.toLong() * node.height.toLong()
        if (nodeArea <= 0L) return false

        // Keep if at least 20% of the text node is inside the selected region (or center is inside).
        val centerX = (node.left + node.right) / 2
        val centerY = (node.top + node.bottom) / 2
        val centerInside = centerX in region.left..regRight && centerY in region.top..regBottom
        return centerInside || (interArea.toFloat() / nodeArea.toFloat()) >= 0.20f
    }
}
