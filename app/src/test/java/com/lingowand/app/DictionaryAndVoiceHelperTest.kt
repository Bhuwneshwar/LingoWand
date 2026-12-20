package com.lingowand.app

import com.lingowand.app.data.repository.DictionarySeeder
import com.lingowand.app.domain.models.DictionaryEntry
import com.lingowand.app.features.dictionary.DictionaryFilter
import com.lingowand.app.features.dictionary.DictionarySearchHelper
import com.lingowand.app.features.voice.TtsSentenceSplitter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DictionaryAndVoiceHelperTest {

    @Test
    fun splitsSentencesForPlayPauseTtsSequencing() {
        val sentences = TtsSentenceSplitter.splitSentences("Hello world! यह काम करता है। Next sentence?")
        assertEquals(3, sentences.size)
        assertEquals("Hello world!", sentences[0])
        assertEquals("यह काम करता है।", sentences[1])
        assertEquals("Next sentence?", sentences[2])
    }

    @Test
    fun filtersDictionaryByCategoryQueryAndSavedFlag() {
        val entries = DictionarySeeder.starterEntries().map {
            DictionaryEntry(
                id = it.id,
                word = it.word,
                partOfSpeech = it.partOfSpeech,
                definition = it.definition,
                exampleSentence = it.exampleSentence,
                hindiTranslation = it.hindiTranslation,
                bengaliTranslation = it.bengaliTranslation,
                odiaTranslation = it.odiaTranslation,
                category = it.category,
                isPhrase = it.isPhrase,
                isSaved = it.id == "w_water",
            )
        }

        val savedOnly = DictionarySearchHelper.filterEntries(entries, "", DictionaryFilter.SAVED)
        assertEquals(1, savedOnly.size)
        assertEquals("Water", savedOnly.first().word)

        val phraseMatch = DictionarySearchHelper.filterEntries(entries, "station", DictionaryFilter.PHRASES)
        assertTrue(phraseMatch.any { it.id == "p_where_station" })
    }
}
