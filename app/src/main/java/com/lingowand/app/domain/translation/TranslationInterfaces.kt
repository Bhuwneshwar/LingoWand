package com.lingowand.app.domain.translation

import com.lingowand.app.domain.models.TranslationOutcome

interface OfflineLanguageIdentifier {
    suspend fun identifyLanguage(text: String): String?
}

interface OfflineTranslationEngine {
    val engineName: String
    fun supportsPair(sourceCode: String, targetCode: String): Boolean
    suspend fun isPairAvailableOffline(sourceCode: String, targetCode: String): Boolean
    suspend fun translate(
        text: String,
        sourceCode: String,
        targetCode: String,
    ): TranslationOutcome

    fun releaseUnusedModels()
}
