package com.pixelnetica.easyscan.data

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.AutoMigrationSpec
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        Page::class,
        Representation::class,
        Input::class,
        Original::class,
        Pending::class,
        Complete::class,
        Output::class,
        Text::class,
        Recognition::class,
        DataFile::class,
        ShareSession::class,
        ShareItem::class,
    ],
    views = [
        UselessFile::class,
        PageState::class,
        ShareItemState::class,
        PendingShares::class,
            ],
    version = 7,
    exportSchema = true,
    autoMigrations = [
        // "Pending" table and page status was added
        AutoMigration(from = 1, to = 2),
        // "UselessFile" db-view was changed
        AutoMigration(from = 2, to = 3),
        // "detectOrientation" field was added
        AutoMigration(from = 3, to = 4),
        // "statusCount" field was added.
        AutoMigration(from = 4, to = 5),
        AutoMigration(from = 5, to = 6),
        AutoMigration(from = 6, to = 7, spec = EasyScanDatabase.SavedRecognitionShadows::class),
            ],
    )
@TypeConverters(EasyScanConverters::class)
abstract class EasyScanDatabase: RoomDatabase() {
    class SavedRecognitionShadows : AutoMigrationSpec {
        override fun onPostMigrate(db: SupportSQLiteDatabase) {
            // Before this upgrade an effective shadow change retired the saved recognition.
            db.execSQL("""
                UPDATE Text SET recognitionShadows = (
                    SELECT Complete.completedShadows FROM Complete WHERE completeId = Text.textId
                )
                WHERE recognitionProfile IS NOT NULL AND recognitionId IS NOT NULL
                    AND original IS NOT NULL AND modified IS NOT NULL
                    AND EXISTS (SELECT 1 FROM Complete WHERE completeId = Text.textId AND completedShadows IS NOT NULL)
                    AND EXISTS (SELECT 1 FROM Page WHERE pageId = Text.textId AND recognitionStatus % 2 = 1)
            """.trimIndent())
        }
    }

    abstract fun easyScanDao(): EasyScanDao
}