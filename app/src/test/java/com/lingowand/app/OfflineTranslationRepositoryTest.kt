package com.lingowand.app

import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.data.translation.TranslationCoordinator
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.domain.translation.OfflineLanguageIdentifier
import com.lingowand.app.domain.translation.OfflineTranslationEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineTranslationRepositoryTest {

    private val dispatchers = AppDispatchers(
        io = Dispatchers.Unconfined,
        default = Dispatchers.Unconfined,
        main = Dispatchers.Unconfined,
    )

    private class FakeIdentifier(private val detectedCode: String?) : OfflineLanguageIdentifier {
        override suspend fun identifyLanguage(text: String): String? = detectedCode
    }

    private class FakeEngine(
        private val supported: Set<Pair<String, String>>,
        private val downloaded: Boolean,
    ) : OfflineTranslationEngine {
        override val engineName: String = "FakeEngine"
        override fun supportsPair(sourceCode: String, targetCode: String): Boolean =
            (sourceCode to targetCode) in supported

        override suspend fun isPairAvailableOffline(sourceCode: String, targetCode: String): Boolean =
            downloaded

        override suspend fun translate(
            text: String,
            sourceCode: String,
            targetCode: String,
        ): TranslationOutcome = TranslationOutcome.Success(
            translatedText = "[$targetCode]$text",
            detectedSourceLanguageCode = sourceCode,
            engineName = engineName,
        )

        override fun releaseUnusedModels() = Unit
    }

    @Test
    fun returnsModelUnavailableWhenOfflinePackNotInstalled() = runTest {
        val coordinator = TranslationCoordinator(
            languageIdentifier = FakeIdentifier("en"),
            engines = listOf(FakeEngine(setOf("en" to "hi"), downloaded = false)),
            dispatchers = dispatchers,
        )
        val outcome = coordinator.translateOffline(
            text = "Hello world",
            sourceLanguageCode = "en",
            targetLanguageCode = "hi",
        )
        assertTrue(outcome is TranslationOutcome.ModelUnavailable)
    }

    @Test
    fun returnsUnsupportedPairForOdiaWithoutFakeTranslation() = runTest {
        val coordinator = TranslationCoordinator(
            languageIdentifier = FakeIdentifier("en"),
            engines = listOf(FakeEngine(setOf("en" to "hi"), downloaded = true)),
            dispatchers = dispatchers,
        )
        val outcome = coordinator.translateOffline(
            text = "Hello",
            sourceLanguageCode = "en",
            targetLanguageCode = "or",
        )
        assertTrue(outcome is TranslationOutcome.UnsupportedPair)
    }

    @Test
    fun autoDetectsLanguageAndTranslatesWhenModelReady() = runTest {
        val coordinator = TranslationCoordinator(
            languageIdentifier = FakeIdentifier("en"),
            engines = listOf(FakeEngine(setOf("en" to "bn"), downloaded = true)),
            dispatchers = dispatchers,
        )
        val outcome = coordinator.translateOffline(
            text = "Good morning",
            sourceLanguageCode = "auto",
            targetLanguageCode = "bn",
        )
        assertTrue(outcome is TranslationOutcome.Success)
        val success = outcome as TranslationOutcome.Success
        assertEquals("en", success.detectedSourceLanguageCode)
        assertEquals("[bn]Good morning", success.translatedText)
    }
}
