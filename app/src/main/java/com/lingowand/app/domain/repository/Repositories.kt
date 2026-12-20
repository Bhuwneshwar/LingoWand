package com.lingowand.app.domain.repository

import com.lingowand.app.domain.models.LanguageModelInfo
import com.lingowand.app.domain.models.TranslationOrigin
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.domain.models.TranslationRecord
import kotlinx.coroutines.flow.Flow

interface TranslationRepository {
    suspend fun translateOffline(
        text: String,
        sourceLanguageCode: String,
        targetLanguageCode: String,
        origin: TranslationOrigin = TranslationOrigin.TEXT,
    ): TranslationOutcome

    suspend fun detectLanguageOffline(text: String): String?
}

interface ModelRepository {
    val models: Flow<List<LanguageModelInfo>>
    suspend fun isTranslationPairReady(sourceCode: String, targetCode: String): Boolean
    suspend fun refreshCatalog()
    suspend fun downloadModel(modelId: String)
    suspend fun pauseDownload(modelId: String)
    suspend fun cancelDownload(modelId: String)
    suspend fun deleteModel(modelId: String)
}

interface HistoryRepository {
    val records: Flow<List<TranslationRecord>>
    val favorites: Flow<List<TranslationRecord>>
    suspend fun saveRecord(record: TranslationRecord)
    suspend fun toggleFavorite(recordId: String)
    suspend fun deleteRecord(recordId: String)
    suspend fun clearAll()
}
