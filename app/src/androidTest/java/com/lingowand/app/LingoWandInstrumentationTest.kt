package com.lingowand.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.core.database.LingoWandDatabase
import com.lingowand.app.data.repository.RoomDictionaryRepository
import com.lingowand.app.data.repository.RoomHistoryRepository
import com.lingowand.app.domain.models.TranslationOrigin
import com.lingowand.app.domain.models.TranslationRecord
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LingoWandInstrumentationTest {

    private lateinit var db: LingoWandDatabase

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, LingoWandDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun roomHistoryAndDictionaryPersistOffline() = runBlocking {
        val dispatchers = AppDispatchers()
        val historyRepo = RoomHistoryRepository(db.translationHistoryDao(), dispatchers)
        historyRepo.saveRecord(
            TranslationRecord(
                id = "rec-1",
                sourceText = "Hello",
                translatedText = "नमस्ते",
                sourceLanguageCode = "en",
                targetLanguageCode = "hi",
                timestampMillis = 1_000L,
                isFavorite = false,
                origin = TranslationOrigin.TEXT,
            ),
        )
        historyRepo.toggleFavorite("rec-1")
        val favorites = historyRepo.favorites.first()
        assertEquals(1, favorites.size)
        assertTrue(favorites.first().isFavorite)

        val dictRepo = RoomDictionaryRepository(db.dictionaryDao(), dispatchers)
        dictRepo.addCustomVocabulary("Wand", "A handheld rod", "छड़ी", "লাঠি", "ବାଡ଼ି")
        val entries = dictRepo.entries.first()
        assertTrue(entries.any { it.word == "Wand" && it.isSaved })
    }
}
