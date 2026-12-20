package com.lingowand.app.data.repository

import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.core.database.TranslationHistoryDao
import com.lingowand.app.core.database.TranslationRecordEntity
import com.lingowand.app.domain.models.TranslationOrigin
import com.lingowand.app.domain.models.TranslationRecord
import com.lingowand.app.domain.repository.HistoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * Room-backed local translation history and favorites repository.
 */
class RoomHistoryRepository(
    private val dao: TranslationHistoryDao,
    private val dispatchers: AppDispatchers,
) : HistoryRepository {

    override val records: Flow<List<TranslationRecord>> = dao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    override val favorites: Flow<List<TranslationRecord>> = dao.observeFavorites().map { entities ->
        entities.map { it.toDomain() }
    }

    override suspend fun saveRecord(record: TranslationRecord) = withContext(dispatchers.io) {
        dao.upsert(record.toEntity())
    }

    override suspend fun toggleFavorite(recordId: String) = withContext(dispatchers.io) {
        dao.toggleFavorite(recordId)
    }

    override suspend fun deleteRecord(recordId: String) = withContext(dispatchers.io) {
        dao.deleteById(recordId)
    }

    override suspend fun clearAll() = withContext(dispatchers.io) {
        dao.clearAll()
    }

    private fun TranslationRecordEntity.toDomain(): TranslationRecord = TranslationRecord(
        id = id,
        sourceText = sourceText,
        translatedText = translatedText,
        sourceLanguageCode = sourceLanguageCode,
        targetLanguageCode = targetLanguageCode,
        timestampMillis = timestampMillis,
        isFavorite = isFavorite,
        origin = TranslationOrigin.entries.firstOrNull { it.name == origin } ?: TranslationOrigin.TEXT,
    )

    private fun TranslationRecord.toEntity(): TranslationRecordEntity = TranslationRecordEntity(
        id = id,
        sourceText = sourceText,
        translatedText = translatedText,
        sourceLanguageCode = sourceLanguageCode,
        targetLanguageCode = targetLanguageCode,
        timestampMillis = timestampMillis,
        isFavorite = isFavorite,
        origin = origin.name,
    )
}
