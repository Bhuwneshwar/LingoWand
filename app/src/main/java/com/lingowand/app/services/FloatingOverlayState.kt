package com.lingowand.app.services

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Normalized [0f..1f] rectangle representing a user-selected screen region.
 */
data class NormalizedScreenRegion(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
)

data class PixelRect(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

/**
 * Pure-Kotlin geometry and secure-frame helpers for screen region capture.
 */
object ScreenRegionCropMath {

    fun toPixelRect(
        region: NormalizedScreenRegion,
        bitmapWidth: Int,
        bitmapHeight: Int,
    ): PixelRect {
        val l = (min(region.left, region.right).coerceIn(0f, 1f) * bitmapWidth).roundToInt()
            .coerceIn(0, max(0, bitmapWidth - 1))
        val t = (min(region.top, region.bottom).coerceIn(0f, 1f) * bitmapHeight).roundToInt()
            .coerceIn(0, max(0, bitmapHeight - 1))
        val r = (max(region.left, region.right).coerceIn(0f, 1f) * bitmapWidth).roundToInt()
            .coerceIn(l + 1, bitmapWidth)
        val b = (max(region.top, region.bottom).coerceIn(0f, 1f) * bitmapHeight).roundToInt()
            .coerceIn(t + 1, bitmapHeight)
        return PixelRect(left = l, top = t, width = r - l, height = b - t)
    }

    /**
     * Android SurfaceFlinger blanks protected/FLAG_SECURE surfaces to solid black (alpha=255, RGB=0).
     * Detecting an all-black sampled buffer lets us surface an honest notice instead of silent failure.
     */
    fun isUniformBlackFrame(sampledArgbPixels: IntArray): Boolean {
        if (sampledArgbPixels.isEmpty()) return true
        for (px in sampledArgbPixels) {
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            if (r > 3 || g > 3 || b > 3) {
                return false
            }
        }
        return true
    }
}

enum class WandCaptureMode(val label: String, val description: String) {
    SCREEN_READER_WITH_OCR_FALLBACK(
        label = "Screen Reader + Optional Image OCR",
        description = "Reads visible app text directly without screen recording; offers 1-tap Image OCR only if no text nodes exist",
    ),
    SCREEN_READER_ONLY(
        label = "Screen Reader Only",
        description = "Never uses MediaProjection screen capture; reads UI text exclusively via Accessibility",
    ),
}

data class FloatingWandSessionState(
    val overlayRunning: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val captureSessionActive: Boolean = false,
    val captureMode: WandCaptureMode = WandCaptureMode.SCREEN_READER_WITH_OCR_FALLBACK,
    val ocrLanguageHints: List<String> = listOf("en"),
    val targetLanguageCode: String = "hi",
    val pendingRegionToCapture: NormalizedScreenRegion? = null,
)

/**
 * Shared coordinator state observed by FloatingOverlayService, ScreenCaptureService,
 * LingoWandAccessibilityService, and FloatingWandSettingsScreen.
 */
class FloatingWandStateRepository {
    private val _state = MutableStateFlow(FloatingWandSessionState())
    val state: StateFlow<FloatingWandSessionState> = _state.asStateFlow()

    fun setOverlayRunning(running: Boolean) {
        _state.update { it.copy(overlayRunning = running) }
    }

    fun setAccessibilityEnabled(enabled: Boolean) {
        _state.update { it.copy(accessibilityEnabled = enabled) }
    }

    fun setCaptureSessionActive(active: Boolean) {
        _state.update { it.copy(captureSessionActive = active) }
    }

    fun setCaptureMode(mode: WandCaptureMode) {
        _state.update { it.copy(captureMode = mode) }
    }

    fun setOcrLanguageHints(hints: List<String>) {
        _state.update { it.copy(ocrLanguageHints = hints) }
    }

    fun setTargetLanguageCode(code: String) {
        _state.update { it.copy(targetLanguageCode = code) }
    }

    fun setPendingRegion(region: NormalizedScreenRegion?) {
        _state.update { it.copy(pendingRegionToCapture = region) }
    }
}
