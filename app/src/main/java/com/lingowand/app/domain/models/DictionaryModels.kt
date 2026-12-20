package com.lingowand.app.domain.models

data class DictionaryEntry(
    val id: String,
    val word: String,
    val partOfSpeech: String,
    val definition: String,
    val exampleSentence: String,
    val hindiTranslation: String,
    val bengaliTranslation: String,
    val odiaTranslation: String,
    val category: String,
    val isPhrase: Boolean,
    val isSaved: Boolean = false,
)
