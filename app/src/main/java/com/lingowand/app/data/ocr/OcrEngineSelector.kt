package com.lingowand.app.data.ocr

import com.lingowand.app.domain.models.OcrAccuracyPreset
import com.lingowand.app.domain.ocr.OcrEngine

/**
 * Capability-driven engine selector that routes each script/language strictly to compatible,
 * locally available OCR engines instead of invoking every engine indiscriminately.
 */
class OcrEngineSelector(
    private val engines: List<OcrEngine>,
) {
    /**
     * Returns ordered list of compatible, ready engines for [languageHints].
     * In [OcrAccuracyPreset.MAXIMUM_ACCURACY], returns up to 2 compatible engines for cross-validation.
     * In [OcrAccuracyPreset.BALANCED], returns the highest-priority compatible ready engine.
     */
    suspend fun selectEngines(
        languageHints: List<String>,
        preset: OcrAccuracyPreset,
    ): List<OcrEngine> {
        val normalizedHints = if (languageHints.isEmpty()) listOf("en") else languageHints

        val compatibleAndReady = engines
            .sortedBy { it.capabilities().priorityRank }
            .filter { engine ->
                val supported = engine.capabilities().supportedLanguageCodes
                normalizedHints.any { hint ->
                    hint in supported && engine.isReadyFor(hint)
                }
            }

        return when (preset) {
            OcrAccuracyPreset.MAXIMUM_ACCURACY -> compatibleAndReady.take(2)
            OcrAccuracyPreset.BALANCED -> compatibleAndReady.take(1)
        }
    }

    /**
     * Returns all engines that theoretically support [languageCode] even if their offline model
     * has not been downloaded yet (used to explain missing model requirements honestly).
     */
    fun compatibleEngineNamesFor(languageCode: String): List<String> =
        engines
            .filter { languageCode in it.capabilities().supportedLanguageCodes }
            .sortedBy { it.capabilities().priorityRank }
            .map { it.engineId.displayName }
}
