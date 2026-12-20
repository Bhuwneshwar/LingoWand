package com.lingowand.app.domain.models

/**
 * Writing script families used by the OCR capability registry to route inputs
 * to compatible recognition engines without running incompatible models.
 */
enum class ScriptFamily(val displayName: String) {
    LATIN("Latin"),
    DEVANAGARI("Devanagari"),
    BENGALI("Bengali"),
    ODIA("Odia"),
    OTHER("Other"),
}

/**
 * Language metadata and honest engine-support capability flags.
 */
data class Language(
    val code: String,
    val displayName: String,
    val nativeName: String,
    val scriptFamily: ScriptFamily,
    val tesseractCode: String?,
    val mlKitTranslationSupported: Boolean,
    val mlKitOcrSupported: Boolean,
    val paddleOcrSupported: Boolean,
    val isCorePriority: Boolean = false,
) {
    companion object {
        const val AUTO_DETECT_CODE = "auto"

        val AutoDetect = Language(
            code = AUTO_DETECT_CODE,
            displayName = "Auto-detect",
            nativeName = "Detect",
            scriptFamily = ScriptFamily.OTHER,
            tesseractCode = null,
            mlKitTranslationSupported = false,
            mlKitOcrSupported = false,
            paddleOcrSupported = false,
            isCorePriority = true,
        )
    }
}
