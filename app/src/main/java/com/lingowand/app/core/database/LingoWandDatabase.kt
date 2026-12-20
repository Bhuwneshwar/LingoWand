package com.lingowand.app.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        TranslationRecordEntity::class,
        InstalledModelEntity::class,
        DictionaryEntryEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class LingoWandDatabase : RoomDatabase() {
    abstract fun translationHistoryDao(): TranslationHistoryDao
    abstract fun installedModelDao(): InstalledModelDao
    abstract fun dictionaryDao(): DictionaryDao

    companion object {
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `dictionary_entries` (
                        `id` TEXT NOT NULL PRIMARY KEY,
                        `word` TEXT NOT NULL,
                        `partOfSpeech` TEXT NOT NULL,
                        `definition` TEXT NOT NULL,
                        `exampleSentence` TEXT NOT NULL,
                        `hindiTranslation` TEXT NOT NULL,
                        `bengaliTranslation` TEXT NOT NULL,
                        `odiaTranslation` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `isPhrase` INTEGER NOT NULL,
                        `isSaved` INTEGER NOT NULL
                    )
                    """.trimIndent(),
                )
            }
        }

        fun build(context: Context): LingoWandDatabase =
            Room.databaseBuilder(
                context.applicationContext,
                LingoWandDatabase::class.java,
                "lingowand_local.db",
            )
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
