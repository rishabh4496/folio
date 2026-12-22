package com.folio.core.database

import androidx.room.Database
import androidx.room.migration.Migration
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import com.folio.core.domain.model.ExtensionRepo

@Database(
    entities = [
        MediaEntity::class,
        MediaFtsEntity::class,
        ChapterEntity::class,
        EpisodeEntity::class,
        CategoryEntity::class,
        MediaCategoryCrossRefEntity::class,
        ReadingHistoryEntity::class,
        TrackingRecordEntity::class,
        ExtensionRepoEntity::class,
        SourceVisualPresetEntity::class,
        GlobalTagBlacklistEntity::class,
    ],
    version = 2,
    exportSchema = true,
)
@TypeConverters(FolioTypeConverters::class)
abstract class FolioDatabase : RoomDatabase() {
    abstract fun mediaDao(): MediaDao
    abstract fun chapterDao(): ChapterDao
    abstract fun episodeDao(): EpisodeDao
    abstract fun categoryDao(): CategoryDao
    abstract fun historyDao(): HistoryDao
    abstract fun trackingDao(): TrackingDao
    abstract fun extensionRepoDao(): ExtensionRepoDao
    abstract fun visualPresetDao(): VisualPresetDao
    abstract fun globalTagBlacklistDao(): GlobalTagBlacklistDao

    companion object {
        fun migration1To2(defaultRepos: List<ExtensionRepo>) = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE extension_repos ADD COLUMN type TEXT NOT NULL DEFAULT 'CUSTOM'")
                db.execSQL("ALTER TABLE extension_repos ADD COLUMN isBuiltInDefault INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE extension_repos ADD COLUMN signingKeyFingerprint TEXT")
                DefaultExtensionRepos.seed(db, defaultRepos)
            }
        }
    }
}
