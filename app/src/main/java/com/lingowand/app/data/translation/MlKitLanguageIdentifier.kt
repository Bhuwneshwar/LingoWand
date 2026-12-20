package com.lingowand.app.data.translation

import com.google.mlkit.nl.languageid.LanguageIdentification
import com.google.mlkit.nl.languageid.LanguageIdentificationOptions
import com.google.mlkit.nl.languageid.LanguageIdentifier
import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.core.common.LanguageRegistry
import com.lingowand.app.core.common.awaitTask
import com.lingowand.app.domain.translation.OfflineLanguageIdentifier
import kotlinx.coroutines.withContext

/**
 * On-device language identification backed by bundled ML Kit Language ID (17.0.6).
 * Falls back to Unicode script-range heuristics only for Odia (which ML Kit Language ID
 * does not cover directly) so Odia input is recognized honestly without cloud calls.
 */
class MlKitLanguageIdentifier(
    private val dispatchers: AppDispatchers,
) : OfflineLanguageIdentifier {

    private val client: LanguageIdentifier by lazy {
        LanguageIdentification.getClient(
            LanguageIdentificationOptions.Builder()
                .setConfidenceThreshold(0.5f)
                .build(),
        )
    }

    override suspend fun identifyLanguage(text: String): String? = withContext(dispatchers.default) {
        val sample = text.trim().take(600)
        if (sample.isEmpty()) return@withContext null

        // Check Odia Unicode block (U+0B00..U+0B7F) explicitly since ML Kit Language ID omits Odia.
        if (containsOdiaScript(sample)) {
            return@withContext LanguageRegistry.odia.code
        }

        runCatching {
            val tag = client.identifyLanguage(sample).awaitTask()
            if (tag == LanguageIdentifier.UNDETERMINED_LANGUAGE_TAG) {
                null
            } else {
                LanguageRegistry.findByCode(tag)?.code
            }
        }.getOrNull()
    }

    private fun containsOdiaScript(text: String): Boolean {
        var odiaChars = 0
        for (ch in text) {
            if (ch in '\u0B00'..'\u0B7F') {
                odiaChars++
                if (odiaChars >= 2) return true
            }
        }
        return false
    }
}
