package com.lingowand.app.core.database

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "translation_history")
data class TranslationRecordEntity(
    @PrimaryKey val id: String,
    val sourceText: String,
    val translatedText: String,
    val sourceLanguageCode: String,
    val targetLanguageCode: String,
    val timestampMillis: Long,
    val isFavorite: Boolean,
    val origin: String,
)

@Entity(tableName = "installed_models")
data class InstalledModelEntity(
    @PrimaryKey val modelId: String,
    val version: String,
    val localPath: String,
    val sizeBytes: Long,
    val sha256: String,
    val installedAtMillis: Long,
)

@Entity(tableName = "dictionary_entries")
data class DictionaryEntryEntity(
    @PrimaryKey val id: String,
    val word: String,
    val partOfSpeech: String,
    val definition: String,
    val exampleSentence: String,
    val hindiTranslation: String,
    val bengaliTranslation: String,
    val odiaTranslation: String,
    val category: String,
    val isPhrase: Boolean,
    val isSaved: Boolean,
)

@Dao
interface TranslationHistoryDao {
    @Query("SELECT * FROM translation_history ORDER BY timestampMillis DESC")
    fun observeAll(): Flow<List<TranslationRecordEntity>>

    @Query("SELECT * FROM translation_history WHERE isFavorite = 1 ORDER BY timestampMillis DESC")
    fun observeFavorites(): Flow<List<TranslationRecordEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: TranslationRecordEntity)

    @Query("UPDATE translation_history SET isFavorite = NOT isFavorite WHERE id = :id")
    suspend fun toggleFavorite(id: String)

    @Query("DELETE FROM translation_history WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("DELETE FROM translation_history")
    suspend fun clearAll()
}

@Dao
interface InstalledModelDao {
    @Query("SELECT * FROM installed_models")
    fun observeAll(): Flow<List<InstalledModelEntity>>

    @Query("SELECT * FROM installed_models WHERE modelId = :modelId LIMIT 1")
    suspend fun findById(modelId: String): InstalledModelEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: InstalledModelEntity)

    @Query("DELETE FROM installed_models WHERE modelId = :modelId")
    suspend fun deleteById(modelId: String)
}

@Dao
interface DictionaryDao {
    @Query("SELECT * FROM dictionary_entries ORDER BY isSaved DESC, isPhrase ASC, word ASC")
    fun observeAll(): Flow<List<DictionaryEntryEntity>>

    @Query("SELECT COUNT(*) FROM dictionary_entries")
    suspend fun count(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(entries: List<DictionaryEntryEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: DictionaryEntryEntity)

    @Query("UPDATE dictionary_entries SET isSaved = NOT isSaved WHERE id = :id")
    suspend fun toggleSaved(id: String)
}
