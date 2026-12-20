package com.lingowand.app.core.common

import com.lingowand.app.domain.models.Language
import com.lingowand.app.domain.models.ScriptFamily

/**
 * Central registry of supported languages and honest per-engine compatibility.
 *
 * Initial priority languages: English, Hindi, Bengali, and Odia, with extensible
 * entries for additional languages.
 */
object LanguageRegistry {

    val english = Language(
        code = "en",
        displayName = "English",
        nativeName = "English",
        scriptFamily = ScriptFamily.LATIN,
        tesseractCode = "eng",
        mlKitTranslationSupported = true,
        mlKitOcrSupported = true,
        paddleOcrSupported = true,
        isCorePriority = true,
    )

    val hindi = Language(
        code = "hi",
        displayName = "Hindi",
        nativeName = "हिन्दी",
        scriptFamily = ScriptFamily.DEVANAGARI,
        tesseractCode = "hin",
        mlKitTranslationSupported = true,
        mlKitOcrSupported = true,
        paddleOcrSupported = true,
        isCorePriority = true,
    )

    val bengali = Language(
        code = "bn",
        displayName = "Bengali",
        nativeName = "বাংলা",
        scriptFamily = ScriptFamily.BENGALI,
        tesseractCode = "ben",
        mlKitTranslationSupported = true,
        mlKitOcrSupported = false,
        paddleOcrSupported = false,
        isCorePriority = true,
    )

    val odia = Language(
        code = "or",
        displayName = "Odia",
        nativeName = "ଓଡ଼ିଆ",
        scriptFamily = ScriptFamily.ODIA,
        tesseractCode = "ori",
        // Google ML Kit On-Device Translation does not include Odia (or);
        // alternative downloadable translation models are required for Odia pairs.
        mlKitTranslationSupported = false,
        mlKitOcrSupported = false,
        paddleOcrSupported = false,
        isCorePriority = true,
    )

    val spanish = Language(
        code = "es",
        displayName = "Spanish",
        nativeName = "Español",
        scriptFamily = ScriptFamily.LATIN,
        tesseractCode = "spa",
        mlKitTranslationSupported = true,
        mlKitOcrSupported = true,
        paddleOcrSupported = true,
    )

    val french = Language(
        code = "fr",
        displayName = "French",
        nativeName = "Français",
        scriptFamily = ScriptFamily.LATIN,
        tesseractCode = "fra",
        mlKitTranslationSupported = true,
        mlKitOcrSupported = true,
        paddleOcrSupported = true,
    )

    val german = Language(
        code = "de",
        displayName = "German",
        nativeName = "Deutsch",
        scriptFamily = ScriptFamily.LATIN,
        tesseractCode = "deu",
        mlKitTranslationSupported = true,
        mlKitOcrSupported = true,
        paddleOcrSupported = true,
    )

    val tamil = Language(
        code = "ta",
        displayName = "Tamil",
        nativeName = "தமிழ்",
        scriptFamily = ScriptFamily.OTHER,
        tesseractCode = "tam",
        mlKitTranslationSupported = true,
        mlKitOcrSupported = false,
        paddleOcrSupported = false,
    )

    val supportedLanguages: List<Language> = listOf(
        english,
        hindi,
        bengali,
        odia,
        spanish,
        french,
        german,
        tamil,
    )

    val priorityLanguages: List<Language> = supportedLanguages.filter { it.isCorePriority }

    fun findByCode(code: String): Language? =
        if (code == Language.AUTO_DETECT_CODE) {
            Language.AutoDetect
        } else {
            supportedLanguages.firstOrNull { it.code.equals(code, ignoreCase = true) }
        }
}
