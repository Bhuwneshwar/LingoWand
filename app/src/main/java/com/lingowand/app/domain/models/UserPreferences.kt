package com.lingowand.app.domain.models

enum class ThemePreference(val label: String) {
    SYSTEM("System default"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class OcrAccuracyPreset(val label: String, val description: String) {
    MAXIMUM_ACCURACY(
        label = "Maximum accuracy",
        description = "Full preprocessing, upscaling, and multi-engine validation",
    ),
    BALANCED(
        label = "Balanced",
        description = "Essential orientation, contrast enhancement, and primary OCR",
    ),
}

data class UserPreferences(
    val themePreference: ThemePreference = ThemePreference.SYSTEM,
    val defaultSourceLanguageCode: String = Language.AUTO_DETECT_CODE,
    val defaultTargetLanguageCode: String = "hi",
    val ocrAccuracyPreset: OcrAccuracyPreset = OcrAccuracyPreset.MAXIMUM_ACCURACY,
    val floatingWandEnabled: Boolean = false,
    val autoSaveHistory: Boolean = true,
)
