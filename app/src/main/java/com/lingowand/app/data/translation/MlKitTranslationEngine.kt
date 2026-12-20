package com.lingowand.app.data.translation

import android.util.LruCache
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.TranslateRemoteModel
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.core.common.TextChunker
import com.lingowand.app.core.common.awaitTask
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.domain.translation.OfflineTranslationEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

/**
 * Offline translator powered by Google ML Kit On-Device Translation.
 * Uses strict model-availability checks and bounded LRU translator caching for mid-range devices.
 */
class MlKitTranslationEngine(
    private val dispatchers: AppDispatchers,
) : OfflineTranslationEngine {

    override val engineName: String = "ML Kit Offline"

    private val modelManager: RemoteModelManager by lazy { RemoteModelManager.getInstance() }

    private val translatorCache = object : LruCache<String, Translator>(4) {
        override fun entryRemoved(
            evicted: Boolean,
            key: String,
            oldValue: Translator,
            newValue: Translator?,
        ) {
            oldValue.close()
        }
    }

    override fun supportsPair(sourceCode: String, targetCode: String): Boolean =
        TranslateLanguage.fromLanguageTag(sourceCode) != null &&
            TranslateLanguage.fromLanguageTag(targetCode) != null

    override suspend fun isPairAvailableOffline(sourceCode: String, targetCode: String): Boolean =
        withContext(dispatchers.io) {
            val srcTag = TranslateLanguage.fromLanguageTag(sourceCode) ?: return@withContext false
            val dstTag = TranslateLanguage.fromLanguageTag(targetCode) ?: return@withContext false

            val srcReady = if (srcTag == TranslateLanguage.ENGLISH) {
                true
            } else {
                isMlKitModelDownloaded(srcTag)
            }
            val dstReady = if (dstTag == TranslateLanguage.ENGLISH) {
                true
            } else {
                isMlKitModelDownloaded(dstTag)
            }
            srcReady && dstReady
        }

    override suspend fun translate(
        text: String,
        sourceCode: String,
        targetCode: String,
    ): TranslationOutcome = withContext(dispatchers.default) {
        val srcTag = TranslateLanguage.fromLanguageTag(sourceCode)
        val dstTag = TranslateLanguage.fromLanguageTag(targetCode)
        if (srcTag == null || dstTag == null) {
            return@withContext TranslationOutcome.UnsupportedPair(
                sourceLanguageCode = sourceCode,
                targetLanguageCode = targetCode,
                reason = "Language pair $sourceCode → $targetCode is not supported by ML Kit offline translation.",
            )
        }

        if (srcTag == dstTag) {
            return@withContext TranslationOutcome.Success(
                translatedText = text,
                detectedSourceLanguageCode = sourceCode,
                engineName = engineName,
            )
        }

        if (!isPairAvailableOffline(sourceCode, targetCode)) {
            return@withContext TranslationOutcome.ModelUnavailable(
                sourceLanguageCode = sourceCode,
                targetLanguageCode = targetCode,
                reason = "Required offline translation pack(s) for $sourceCode → $targetCode are not downloaded.",
            )
        }

        val translator = getOrCreateTranslator(srcTag, dstTag)
        val segments = TextChunker.segmentParagraphs(text, maxChunkChars = 750)
        val translatedSegments = ArrayList<TextChunker.TextSegment>(segments.size)

        try {
            for (segment in segments) {
                if (segment.text.isBlank()) {
                    translatedSegments += segment
                } else {
                    val output = translator.translate(segment.text).awaitTask()
                    translatedSegments += segment.copy(text = output)
                }
            }
            TranslationOutcome.Success(
                translatedText = TextChunker.joinSegments(translatedSegments),
                detectedSourceLanguageCode = sourceCode,
                engineName = engineName,
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (ex: Exception) {
            TranslationOutcome.Error(
                ex.localizedMessage ?: "Failed to translate text offline.",
            )
        }
    }

    override fun releaseUnusedModels() {
        synchronized(translatorCache) {
            translatorCache.evictAll()
        }
    }

    private suspend fun isMlKitModelDownloaded(translateLangTag: String): Boolean =
        runCatching {
            val remoteModel = TranslateRemoteModel.Builder(translateLangTag).build()
            modelManager.isModelDownloaded(remoteModel).awaitTask()
        }.getOrDefault(false)

    private fun getOrCreateTranslator(srcTag: String, dstTag: String): Translator {
        val key = "$srcTag->$dstTag"
        synchronized(translatorCache) {
            translatorCache.get(key)?.let { return it }
            val options = TranslatorOptions.Builder()
                .setSourceLanguage(srcTag)
                .setTargetLanguage(dstTag)
                .build()
            val client = Translation.getClient(options)
            translatorCache.put(key, client)
            return client
        }
    }
}
