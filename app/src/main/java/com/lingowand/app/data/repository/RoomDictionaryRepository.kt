package com.lingowand.app.data.repository

import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.core.database.DictionaryDao
import com.lingowand.app.core.database.DictionaryEntryEntity
import com.lingowand.app.domain.models.DictionaryEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

interface DictionaryRepository {
    val entries: Flow<List<DictionaryEntry>>
    suspend fun toggleSaved(entryId: String)
    suspend fun addCustomVocabulary(
        word: String,
        definition: String,
        hindi: String,
        bengali: String,
        odia: String,
    )
}

class RoomDictionaryRepository(
    private val dao: DictionaryDao,
    private val dispatchers: AppDispatchers,
) : DictionaryRepository {

    private val scope = CoroutineScope(SupervisorJob() + dispatchers.io)

    init {
        scope.launch {
            if (dao.count() == 0) {
                dao.insertAllIgnore(DictionarySeeder.starterEntries())
            }
        }
    }

    override val entries: Flow<List<DictionaryEntry>> = dao.observeAll().map { list ->
        list.map { it.toDomain() }
    }

    override suspend fun toggleSaved(entryId: String) = withContext(dispatchers.io) {
        dao.toggleSaved(entryId)
    }

    override suspend fun addCustomVocabulary(
        word: String,
        definition: String,
        hindi: String,
        bengali: String,
        odia: String,
    ) = withContext(dispatchers.io) {
        val cleanWord = word.trim()
        if (cleanWord.isEmpty()) return@withContext
        dao.upsert(
            DictionaryEntryEntity(
                id = "custom_${System.currentTimeMillis()}",
                word = cleanWord,
                partOfSpeech = "custom",
                definition = definition.trim().ifEmpty { "Saved vocabulary entry" },
                exampleSentence = "",
                hindiTranslation = hindi.trim(),
                bengaliTranslation = bengali.trim(),
                odiaTranslation = odia.trim(),
                category = "Saved",
                isPhrase = cleanWord.contains(' '),
                isSaved = true,
            ),
        )
    }

    private fun DictionaryEntryEntity.toDomain(): DictionaryEntry = DictionaryEntry(
        id = id,
        word = word,
        partOfSpeech = partOfSpeech,
        definition = definition,
        exampleSentence = exampleSentence,
        hindiTranslation = hindiTranslation,
        bengaliTranslation = bengaliTranslation,
        odiaTranslation = odiaTranslation,
        category = category,
        isPhrase = isPhrase,
        isSaved = isSaved,
    )
}
